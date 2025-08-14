package com.example.nosql1;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.model.LatLng;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import android.view.View;
import android.widget.ProgressBar;

public class DonorActivity extends AppCompatActivity {

    private FusedLocationProviderClient fusedLocationClient;
    private DonorAdapter donorAdapter;
    private List<Donor> donorList;
    private double userLatitude, userLongitude;
    private EditText kmRadiusInput;
    private ProgressBar loadingProgressBar; // Declare ProgressBar

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_donor);

        // Initialize views
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        RecyclerView recyclerView = findViewById(R.id.donorRecyclerView);
        kmRadiusInput = findViewById(R.id.kmRadiusInput);
        Button findDonorsBtn = findViewById(R.id.findDonorsBtn);
        loadingProgressBar = findViewById(R.id.loadingProgressBar); // Initialize ProgressBar

        donorList = new ArrayList<>();
        donorAdapter = new DonorAdapter(donorList, donor -> {
            Intent intent = new Intent(DonorActivity.this, DonorDetailsActivity.class);
            intent.putExtra("donorId", donor.getUserId());
            startActivity(intent);
        });

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(donorAdapter);

        findDonorsBtn.setOnClickListener(v -> {
            String kmRadius = kmRadiusInput.getText().toString();
            if (!kmRadius.isEmpty()) {
                // Show the loading indicator when fetching starts
                loadingProgressBar.setVisibility(View.VISIBLE);
                getCurrentLocation(Double.parseDouble(kmRadius));
            } else {
                Toast.makeText(DonorActivity.this, "Please enter a radius value", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void getCurrentLocation(double kmRadius) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
            return;
        }

        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            if (location != null) {
                userLatitude = location.getLatitude();
                userLongitude = location.getLongitude();
                findNearbyDonors(kmRadius);
            } else {
                // Hide the loading indicator if location fetch fails
                loadingProgressBar.setVisibility(View.GONE);
                Toast.makeText(DonorActivity.this, "Unable to retrieve location", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void findNearbyDonors(double kmRadius) {
        DatabaseReference databaseReference = FirebaseDatabase.getInstance().getReference("Users");

        databaseReference.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot dataSnapshot) {
                donorList.clear(); // Clear the current list
                for (DataSnapshot snapshot : dataSnapshot.getChildren()) {
                    String address = snapshot.child("address").getValue(String.class);
                    String pinCode = snapshot.child("pincode").getValue(String.class);
                    String donorName = snapshot.child("name").getValue(String.class);
                    String userId = snapshot.getKey();

                    // Check if the "Donations" node exists for this donor
                    if (snapshot.hasChild("Donations")) {
                        if (address != null && pinCode != null) {
                            String fullAddress = address + ", " + pinCode;
                            LatLng donorLocation = getLocationFromAddress(fullAddress);

                            if (donorLocation != null) {
                                float[] results = new float[1];
                                Location.distanceBetween(userLatitude, userLongitude, donorLocation.latitude, donorLocation.longitude, results);
                                float distanceInMeters = results[0];
                                double distanceInKm = distanceInMeters / 1000;

                                if (distanceInKm <= kmRadius) {
                                    // Add to donor list with distance
                                    Donor donor = new Donor(userId, donorName, fullAddress, distanceInKm);
                                    donorList.add(donor);
                                }
                            }
                        }
                    }
                }

                // Sort the donor list by distance (nearest first)
                donorList.sort((donor1, donor2) -> Double.compare(donor1.getDistance(), donor2.getDistance()));

                // Notify adapter of data change
                donorAdapter.notifyDataSetChanged();
                // Hide the loading indicator
                loadingProgressBar.setVisibility(View.GONE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError databaseError) {
                Log.e("DonorActivity", "Error fetching donors: " + databaseError.getMessage());
                loadingProgressBar.setVisibility(View.GONE); // Hide loading indicator on error
            }
        });
    }



    private LatLng getLocationFromAddress(String strAddress) {
        Geocoder coder = new Geocoder(this);
        List<Address> address;
        LatLng latLng = null;
        try {
            address = coder.getFromLocationName(strAddress, 5);
            if (address == null) {
                return null;
            }
            Address location = address.get(0);
            latLng = new LatLng(location.getLatitude(), location.getLongitude());
        } catch (IOException e) {
            e.printStackTrace();
        }
        return latLng;
    }

    private boolean isWithinRadius(LatLng donorLocation, double kmRadius) {
        float[] results = new float[1];
        Location.distanceBetween(userLatitude, userLongitude, donorLocation.latitude, donorLocation.longitude, results);
        float distanceInMeters = results[0];
        return distanceInMeters / 1000 <= kmRadius;
    }

    private void removeExpiredDonations(String donorId) {
        DatabaseReference donationsRef = FirebaseDatabase.getInstance().getReference("Users").child(donorId).child("Donations");

        donationsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot dataSnapshot) {
                for (DataSnapshot yearSnapshot : dataSnapshot.getChildren()) {
                    for (DataSnapshot monthSnapshot : yearSnapshot.getChildren()) {
                        for (DataSnapshot dateSnapshot : monthSnapshot.getChildren()) {
                            for (DataSnapshot foodItemSnapshot : dateSnapshot.getChildren()) {
                                String donationDateStr = dateSnapshot.getKey(); // Extract donation date from the node
                                long shelfLife = foodItemSnapshot.child("shelfLife").getValue(Long.class); // Days of shelf life

                                // Parse the donation date
                                SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd", Locale.getDefault());
                                try {
                                    Date donationDate = sdf.parse(donationDateStr);
                                    if (donationDate != null) {
                                        long donationTime = donationDate.getTime();
                                        long currentTime = System.currentTimeMillis();
                                        long daysSinceDonation = (currentTime - donationTime) / (1000 * 60 * 60 * 24);

                                        // If the food item exceeds shelf life, remove it
                                        if (daysSinceDonation > shelfLife) {
                                            foodItemSnapshot.getRef().removeValue();
                                        }
                                    }
                                } catch (ParseException e) {
                                    e.printStackTrace();
                                }
                            }
                        }
                    }
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError databaseError) {
                Log.e("DonorActivity", "Error checking expired donations: " + databaseError.getMessage());
            }
        });
    }
}

