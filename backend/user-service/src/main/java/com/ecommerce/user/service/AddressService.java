package com.ecommerce.user.service;

import com.ecommerce.platform.web.ApiException;
import com.ecommerce.user.api.UserDtos.AddressRequest;
import com.ecommerce.user.domain.Address;
import com.ecommerce.user.repository.AddressRepository;
import com.ecommerce.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Addresses are always looked up by owner, so one customer can never reach another's. */
@Service
public class AddressService {

    static final int MAX_ADDRESSES = 20;

    private final AddressRepository addresses;
    private final UserRepository users;

    public AddressService(AddressRepository addresses, UserRepository users) {
        this.addresses = addresses;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<Address> list(UUID userId) {
        return addresses.findByUserIdOrderByDefaultAddressDescCreatedAtAsc(userId);
    }

    @Transactional
    public Address add(UUID userId, AddressRequest request) {
        if (!users.existsById(userId)) {
            throw ApiException.notFound("User");
        }
        long count = addresses.countByUserId(userId);
        if (count >= MAX_ADDRESSES) {
            throw ApiException.conflict("ADDRESS_LIMIT_REACHED",
                    "A customer can store at most " + MAX_ADDRESSES + " addresses");
        }
        boolean makeDefault = request.defaultAddress() || count == 0;
        if (makeDefault) {
            addresses.clearDefault(userId);
        }
        Address address = Address.create(userId, request.toDetails());
        address.markDefault(makeDefault);
        return addresses.save(address);
    }

    @Transactional
    public Address update(UUID userId, UUID addressId, AddressRequest request) {
        requireOwned(userId, addressId);
        if (request.defaultAddress()) {
            addresses.clearDefault(userId);
        }
        // Reloaded because clearDefault empties the persistence context.
        Address address = requireOwned(userId, addressId);
        address.update(request.toDetails());
        if (request.defaultAddress()) {
            address.markDefault(true);
        }
        return addresses.save(address);
    }

    @Transactional
    public void delete(UUID userId, UUID addressId) {
        Address address = requireOwned(userId, addressId);
        addresses.delete(address);
        addresses.flush();
        if (address.isDefaultAddress()) {
            list(userId).stream().findFirst().ifPresent(next -> next.markDefault(true));
        }
    }

    private Address requireOwned(UUID userId, UUID addressId) {
        return addresses.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> ApiException.notFound("Address"));
    }
}
